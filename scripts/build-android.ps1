param(
    [string]$Task = "assembleDebug"
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $PSScriptRoot
$Gradle = Join-Path $Root ".tools\gradle\gradle-8.10.2\bin\gradle.bat"
$GradleHome = Join-Path $Root ".tools\gradle-home"
$AndroidDir = Join-Path $Root "android"

if (-not (Test-Path $Gradle)) {
    throw "Project-local Gradle not found at $Gradle"
}

$env:GRADLE_USER_HOME = $GradleHome
if (-not $env:JAVA_HOME) {
    $jdk = "C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
    if (Test-Path $jdk) { $env:JAVA_HOME = $jdk }
}

# Generate local.properties if missing (using local Android SDK)
$localProps = Join-Path $AndroidDir "local.properties"
if (-not (Test-Path $localProps)) {
    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { "$env:LOCALAPPDATA\Android\Sdk" }
    if (-not (Test-Path $sdk)) {
        throw "Android SDK not found. Set ANDROID_HOME or create android\local.properties with sdk.dir=..."
    }
    $escaped = $sdk.Replace("\", "\\").Replace(":", "\:")
    "sdk.dir=$escaped" | Set-Content -Path $localProps -Encoding ASCII
}

Set-Location $AndroidDir
& $Gradle $Task --no-daemon
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
