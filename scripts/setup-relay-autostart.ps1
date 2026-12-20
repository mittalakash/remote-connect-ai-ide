param(
    [string]$TaskName = "RemoteConnectAIIDE-Relay"
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$RelayScript = Join-Path $Root "scripts\run-relay.ps1"

if (-not (Test-Path $RelayScript)) {
    throw "Relay launcher not found at $RelayScript"
}

$Action = New-ScheduledTaskAction `
    -Execute "powershell.exe" `
    -Argument "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$RelayScript`""

$Trigger = New-ScheduledTaskTrigger -AtStartup

$Settings = New-ScheduledTaskSettingsSet `
    -AllowStartIfOnBatteries `
    -DontStopIfGoingOnBatteries `
    -StartWhenAvailable `
    -RestartCount 5 `
    -RestartInterval (New-TimeSpan -Minutes 1)

Register-ScheduledTask `
    -TaskName $TaskName `
    -Action $Action `
    -Trigger $Trigger `
    -Settings $Settings `
    -RunLevel Highest `
    -User "SYSTEM" `
    -Force

Write-Host "Registered Windows Scheduled Task '$TaskName' to auto-start the Relay Server at boot."
Write-Host "To remove later: Unregister-ScheduledTask -TaskName '$TaskName' -Confirm:`$false"
