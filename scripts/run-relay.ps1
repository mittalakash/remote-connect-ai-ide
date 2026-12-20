param(
    [string]$BindHost = "127.0.0.1",
    [int]$Port = 8787
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$Python = Join-Path $Root ".tools\venv\Scripts\python.exe"

if (-not (Test-Path $Python)) {
    throw "Project-local venv not found at $Python"
}

if (-not (Test-Path (Join-Path $Root ".env")) -and (Test-Path (Join-Path $Root ".env.example"))) {
    Copy-Item (Join-Path $Root ".env.example") (Join-Path $Root ".env")
    Write-Host "Created default .env from .env.example"
}

Set-Location (Join-Path $Root "relay")
Write-Host "Starting Remote Connect AI IDE Relay on http://${BindHost}:${Port} (SQLite: data\relay.db)"
& $Python -m uvicorn app.main:app --host $BindHost --port $Port
