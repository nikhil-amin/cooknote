<#
.SYNOPSIS
    Starts CookNote locally: database, backend and frontend (NFR-DEV-01).

.DESCRIPTION
    1. Checks that the root .env exists and Docker is running.
    2. Starts PostgreSQL with Docker Compose and waits until it is healthy.
    3. Installs frontend dependencies if frontend/node_modules is missing.
    4. Opens the backend and the frontend dev server in two new PowerShell windows.
    5. Waits for the backend status endpoint, then opens the app in the browser.

    Stop everything with scripts\stop-local.ps1, or close the two windows and run
    `docker compose stop`.

.PARAMETER NoBrowser
    Do not open the browser when the app is ready.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File scripts\start-local.ps1
#>
[CmdletBinding()]
param(
    [switch]$NoBrowser
)

# Native tools (docker, npm) write progress to stderr; Windows PowerShell 5.1 would turn that
# into errors under 'Stop', so failures are detected through $LASTEXITCODE instead.
$ErrorActionPreference = 'Continue'

$root = Split-Path -Parent $PSScriptRoot
$envFile = Join-Path $root '.env'
$backendDir = Join-Path $root 'backend'
$frontendDir = Join-Path $root 'frontend'
$pidFile = Join-Path $root 'data\local-run.pids'

function Write-Step([string]$message) {
    Write-Host "==> $message" -ForegroundColor Cyan
}

function Get-EnvSetting([string]$name, [string]$default) {
    $line = Get-Content $envFile | Where-Object { $_ -match "^\s*$name\s*=" } | Select-Object -Last 1
    if ($null -eq $line) { return $default }
    $value = ($line -split '=', 2)[1].Trim()
    if ($value -eq '') { return $default }
    return $value
}

# 1. Prerequisites
if (-not (Test-Path $envFile)) {
    Write-Host "Missing .env. Create it with:  Copy-Item .env.example .env" -ForegroundColor Red
    Write-Host "then set COOKNOTE_DB_PASSWORD in .env and run this script again." -ForegroundColor Red
    exit 1
}

if (Test-Path $pidFile) {
    Write-Host "CookNote seems to be running already (found data\local-run.pids)." -ForegroundColor Yellow
    Write-Host "Run scripts\stop-local.ps1 first." -ForegroundColor Yellow
    exit 1
}

docker info 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) {
    Write-Host "Docker is not running. Start Docker Desktop and try again." -ForegroundColor Red
    exit 1
}

$backendPort = Get-EnvSetting 'COOKNOTE_BACKEND_PORT' '8080'
$frontendPort = Get-EnvSetting 'COOKNOTE_FRONTEND_PORT' '5173'

# 2. Database
Write-Step 'Starting PostgreSQL (docker compose up -d --wait)'
Push-Location $root
try {
    docker compose up -d --wait
    if ($LASTEXITCODE -ne 0) { throw 'docker compose up failed.' }
} finally {
    Pop-Location
}

# 3. Frontend dependencies
if (-not (Test-Path (Join-Path $frontendDir 'node_modules'))) {
    Write-Step 'Installing frontend dependencies (npm ci)'
    Push-Location $frontendDir
    try {
        npm ci
        if ($LASTEXITCODE -ne 0) { throw 'npm ci failed.' }
    } finally {
        Pop-Location
    }
}

# 4. Backend and frontend, each in its own window
Write-Step "Starting backend on port $backendPort (new window)"
$backend = Start-Process powershell -PassThru -ArgumentList @(
    '-NoExit', '-Command',
    "`$Host.UI.RawUI.WindowTitle = 'CookNote backend'; Set-Location '$backendDir'; .\mvnw spring-boot:run"
)

Write-Step "Starting frontend on port $frontendPort (new window)"
$frontend = Start-Process powershell -PassThru -ArgumentList @(
    '-NoExit', '-Command',
    "`$Host.UI.RawUI.WindowTitle = 'CookNote frontend'; Set-Location '$frontendDir'; npm run dev"
)

New-Item -ItemType Directory -Force (Split-Path $pidFile) | Out-Null
"$($backend.Id)`n$($frontend.Id)" | Set-Content -Encoding ascii $pidFile

# 5. Wait for the backend
$statusUrl = "http://localhost:$backendPort/api/v1/status"
$appUrl = "http://localhost:$frontendPort"
Write-Step "Waiting for the backend ($statusUrl); the first run can take a few minutes"
$deadline = (Get-Date).AddMinutes(5)
$ready = $false
while ((Get-Date) -lt $deadline) {
    if ($backend.HasExited) { break }
    try {
        Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 $statusUrl | Out-Null
        $ready = $true
        break
    } catch {
        Start-Sleep -Seconds 2
    }
}

if (-not $ready) {
    Write-Host "The backend did not become ready. Check the 'CookNote backend' window." -ForegroundColor Red
    exit 1
}

Write-Host ''
Write-Host "CookNote is running:" -ForegroundColor Green
Write-Host "  App      $appUrl"
Write-Host "  API      http://localhost:$backendPort/api/v1/status"
Write-Host "  API docs http://localhost:$backendPort/swagger-ui.html"
Write-Host "Stop it with: scripts\stop-local.ps1"

if (-not $NoBrowser) {
    Start-Process $appUrl
}
