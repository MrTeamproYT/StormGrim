[CmdletBinding()]
param(
    [string]$Range = "",
    [switch]$IncludeReleased
)

$ErrorActionPreference = "Stop"

try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {
}

$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    if (-not $Range) {
        git rev-parse --abbrev-ref --symbolic-full-name "@{u}" *> $null
        if ($LASTEXITCODE -eq 0) {
            $Range = "@{u}..HEAD"
        } else {
            $Range = "HEAD~1..HEAD"
        }
    }

    $changed = @(git diff --name-only $Range)
    if ($LASTEXITCODE -ne 0) {
        throw "git diff failed for range '$Range'"
    }

    $entries = @{}
    $dirs = @((Join-Path $PSScriptRoot "unreleased"))
    if ($IncludeReleased) {
        $dirs += (Join-Path $PSScriptRoot "released")
    }

    foreach ($dir in $dirs) {
        if (-not (Test-Path $dir)) { continue }
        foreach ($file in @(Get-ChildItem -Path $dir -Filter *.md -File)) {
            if ($file.Name -eq "README.md" -or $file.Name -eq "TEMPLATE.md") { continue }
            foreach ($line in @(Get-Content -Path $file.FullName -Encoding UTF8)) {
                if ($line -match '^\|\s*`([^`]+)`\s*\|\s*(.+?)\s*\|\s*$') {
                    $path = $matches[1].Trim()
                    $desc = $matches[2].Trim()
                    if (-not $entries.ContainsKey($path)) {
                        $entries[$path] = New-Object System.Collections.Generic.List[string]
                    }
                    if (-not $entries[$path].Contains($desc)) {
                        $entries[$path].Add($desc)
                    }
                }
            }
        }
    }

    Write-Output ("## Changes in " + $Range)
    Write-Output ""

    $missing = New-Object System.Collections.Generic.List[string]
    foreach ($path in $changed) {
        Write-Output ('**`' + $path + '`**')
        if ($entries.ContainsKey($path)) {
            foreach ($desc in $entries[$path]) {
                Write-Output ("- " + $desc)
            }
        } else {
            $missing.Add($path)
            Write-Output "- (no description: add a row to changelog/unreleased/*.md)"
        }
        Write-Output ""
    }

    if ($missing.Count -gt 0) {
        Write-Output ("> Missing descriptions: " + $missing.Count + " file(s).")
    }
} finally {
    Pop-Location
}
