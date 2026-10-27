$ErrorActionPreference = 'Stop'

$repoRoot = $env:LANREPO_REPO
if ([string]::IsNullOrWhiteSpace($repoRoot)) {
    $configPath = Join-Path $env:LOCALAPPDATA 'lanrepo\config.json'
    if (-not (Test-Path -LiteralPath $configPath)) {
        throw "lanrepo is not configured. Run 'lanpub config <lanrepo-folder>' once, or set LANREPO_REPO."
    }
    $config = Get-Content -LiteralPath $configPath -Raw | ConvertFrom-Json
    $repoRoot = $config.repo_root
}

if (-not (Test-Path -LiteralPath $repoRoot)) { throw "lanrepo directory not found: $repoRoot" }
$packageName = 'com.fadcam.beta'
$nextVersionCode = 31
# PowerShell 5.1 cannot parse the repo index; read the versionCode back from lanpub itself.
$status = (& lanpub --repo $repoRoot status) -join "`n"
$listed = [regex]::Match($status, [regex]::Escape($packageName) + '\s+vcode=(\d+)')
if ($listed.Success) { $nextVersionCode = [int]$listed.Groups[1].Value + 1 }

Write-Host "Building Quick Video Recorder for LAN repo (versionCode $nextVersionCode)..."
& .\gradlew.bat assembleDefaultDebug --no-daemon "-PlanReleaseVersionCode=$nextVersionCode"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$apk = Join-Path $PSScriptRoot '..\app\build\outputs\apk\default\debug\app-default-universal-debug.apk'
$apk = [IO.Path]::GetFullPath($apk)
& lanpub --repo $repoRoot add $apk
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& lanpub --repo $repoRoot status
exit $LASTEXITCODE
