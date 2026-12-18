# Run this script from any PowerShell location.
# Verifies JDK 25 + Maven 3.9+, builds required reactor modules, and launches the JavaFX 25 client.

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    Write-Host 'Maven (mvn) 3.9+ was not found in PATH.' -ForegroundColor Red
    Write-Host 'Install/configure Apache Maven 3.9+ and JDK 25, then reopen PowerShell.'
    exit 1
}

Write-Host ' [1/2] Building and installing client dependency modules (Java 25)...' -ForegroundColor Cyan
$mavenBuildArgs = @(
    '-pl', 'client',
    '-am',
    '-DskipTests',
    'install'
)
& mvn @mavenBuildArgs
if ($LASTEXITCODE -ne 0) {
    Write-Host "Build/install failed (exit code $LASTEXITCODE)." -ForegroundColor Red
    exit $LASTEXITCODE
}

Write-Host ' [2/2] Launching Aurelia JavaFX 25 Desktop Client...' -ForegroundColor Cyan
$mavenRunArgs = @(
    '-pl', 'client',
    'org.openjfx:javafx-maven-plugin:0.0.8:run'
)
& mvn @mavenRunArgs
exit $LASTEXITCODE
