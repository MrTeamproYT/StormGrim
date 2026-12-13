[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $PSScriptRoot
$hookPath = Join-Path $root ".git/hooks/pre-push"

$hook = @'
#!/bin/sh
powershell -NoProfile -ExecutionPolicy Bypass -File "changelog/build-description.ps1"
'@

if (-not (Test-Path (Join-Path $root ".git"))) {
    throw "Not a git repository: $root"
}

if (Test-Path $hookPath) {
    $backup = $hookPath + ".backup-" + (Get-Date -Format "yyyyMMdd-HHmmss")
    Move-Item -Path $hookPath -Destination $backup
    Write-Output ("Existing hook saved: " + $backup)
}

[System.IO.File]::WriteAllText($hookPath, $hook.Replace("`r`n", "`n"), (New-Object System.Text.UTF8Encoding($false)))
Write-Output ("Installed pre-push hook: " + $hookPath)
