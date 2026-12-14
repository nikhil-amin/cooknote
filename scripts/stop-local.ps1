<#
.SYNOPSIS
    Stops what scripts\start-local.ps1 started: backend, frontend and database (NFR-DEV-01).

.DESCRIPTION
    Ends every window that start-local.ps1 recorded (backend, frontend and, with -Simulated, the
    simulated AI provider), with their child processes, and stops the PostgreSQL container.
    Database data and photo files are kept.

.PARAMETER KeepDatabase
    Leave the PostgreSQL container running.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\stop-local.ps1
#>
[CmdletBinding()]
param(
    [switch]$KeepDatabase
)

# Native tools (docker, npm) write progress to stderr; Windows PowerShell 5.1 would turn that
# into errors under 'Stop', so failures are detected through $LASTEXITCODE instead.
$ErrorActionPreference = 'Continue'

$root = Split-Path -Parent $PSScriptRoot
$pidFile = Join-Path $root 'data\local-run.pids'

if (Test-Path $pidFile) {
    foreach ($id in Get-Content $pidFile) {
        if ($id -and (Get-Process -Id $id -ErrorAction SilentlyContinue)) {
            Write-Host "==> Stopping process tree $id" -ForegroundColor Cyan
            # /T ends the child processes too (java, node), not just the window.
            taskkill /PID $id /T /F | Out-Null
        }
    }
    Remove-Item $pidFile
} else {
    Write-Host 'No backend or frontend started by start-local.ps1 is recorded.' -ForegroundColor Yellow
}

if (-not $KeepDatabase) {
    Write-Host '==> Stopping PostgreSQL (docker compose stop; data is kept)' -ForegroundColor Cyan
    Push-Location $root
    try {
        docker compose stop
    } finally {
        Pop-Location
    }
}
