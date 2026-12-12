# Writes updates.json, which the app reads to offer app and firmware updates
# (Radio options -> Updates from GitHub).
#
# Release steps:
#   1. Put the new APK in apk/fm-radio-debug.apk and the new firmware in
#      firmware/xiao-firmware-<version>.bin (remove the old .bin).
#   2. Commit and push those files.
#   3. Run this script from the repository root:  .\tools\make-updates-json.ps1
#   4. Commit and push updates.json.
#
# The download links point at the commit from step 2, so they never change and
# GitHub's cache can't serve an older file under the same link.
param(
    [string]$Repo = "stavragi/TEF6686-Android-FM-Radio"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$commit = (git rev-parse HEAD).Trim()
if (git status --porcelain -- apk firmware/*.bin) { throw "Commit the APK and firmware first (step 2)." }
if ((git rev-list --count "origin/main..HEAD") -ne "0") { throw "Push the commit first (step 2)." }

function Get-Release([string]$path) {
    $item = Get-Item $path
    @{
        url    = "https://raw.githubusercontent.com/$Repo/$commit/$($path -replace '\\', '/')"
        sha256 = (Get-FileHash $item.FullName -Algorithm SHA256).Hash.ToLower()
        size   = $item.Length
    }
}

$gradle = Get-Content "android/app/build.gradle.kts" -Raw
$appVersion = [regex]::Match($gradle, 'versionName = "([^"]+)"').Groups[1].Value
$appCode = [int][regex]::Match($gradle, 'versionCode = (\d+)').Groups[1].Value

$bins = @(Get-ChildItem "firmware/xiao-firmware-*.bin")
if ($bins.Count -ne 1) { throw "Expected exactly one firmware/xiao-firmware-*.bin" }
$fwVersion = [regex]::Match($bins[0].Name, 'xiao-firmware-(.+)\.bin').Groups[1].Value

$app = Get-Release "apk/fm-radio-debug.apk"
$fw = Get-Release "firmware/$($bins[0].Name)"

$manifest = [ordered]@{
    app      = [ordered]@{ version = $appVersion; code = $appCode; url = $app.url; sha256 = $app.sha256; size = $app.size }
    firmware = [ordered]@{ version = $fwVersion; url = $fw.url; sha256 = $fw.sha256; size = $fw.size }
}
$json = $manifest | ConvertTo-Json -Depth 3
[System.IO.File]::WriteAllText((Join-Path $root "updates.json"), $json + "`n", (New-Object System.Text.UTF8Encoding $false))
Write-Output "updates.json: app $appVersion ($appCode), firmware $fwVersion, files from commit $commit"
