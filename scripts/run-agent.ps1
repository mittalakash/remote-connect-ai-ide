param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$AgentArgs
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$Python = Join-Path $Root ".tools\venv\Scripts\python.exe"

if (-not (Test-Path $Python)) {
    throw "Project-local venv not found at $Python"
}

Set-Location (Join-Path $Root "agent")
& $Python -m agent.cli @AgentArgs
