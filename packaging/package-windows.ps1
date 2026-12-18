<#
.SYNOPSIS
    Packages the Online Auction System (Aurelia) into a self-contained Windows x64
    desktop application image and optional Windows .exe installer using JDK 25 jpackage.

.DESCRIPTION
    1. Verifies JDK 25 (javac & jpackage) and Apache Maven 3.9+.
    2. Builds all Maven modules with the windows-x64 profile so Windows x64 OpenJFX 25.0.5.1
       native libraries and runtime JARs are staged into client/target/jpackage-input.
    3. Runs JDK 25 jpackage to produce a standalone portable Windows application image
       (dist\AureliaAuction\AureliaAuction.exe) with a bundled Java 25 runtime — target
       Windows users do NOT need a pre-installed JDK or JavaFX SDK.
    4. Optionally builds a native Windows .exe installer (dist\AureliaAuction-2.0.0.exe)
       with Start Menu and Desktop shortcuts when -BuildInstaller is passed (requires WiX Toolset).

.PARAMETER BuildInstaller
    Also generate a Windows .exe installer in addition to the portable app-image.

.PARAMETER SkipTests
    Skip running JUnit tests during the Maven package phase (default: $false).
#>
[CmdletBinding()]
param(
    [switch]$BuildInstaller,
    [switch]$SkipTests
)

$ErrorActionPreference = 'Stop'
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Set-Location -LiteralPath $RepoRoot

Write-Host '=== Aurelia Online Auction System — Windows x64 Packager (Java 25 + JavaFX 25.0.5.1) ===' -ForegroundColor Cyan

if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    throw 'Apache Maven (mvn) 3.9+ was not found in PATH.'
}

$jpackageCmd = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\jpackage.exe'))) {
    $jpackageCmd = Join-Path $env:JAVA_HOME 'bin\jpackage.exe'
} elseif (Get-Command jpackage -ErrorAction SilentlyContinue) {
    $jpackageCmd = (Get-Command jpackage).Source
} else {
    throw 'jpackage was not found. Set JAVA_HOME to JDK 25 LTS and ensure JAVA_HOME\bin is on PATH.'
}

$jpVersion = (& $jpackageCmd --version).Trim()
if (-not ($jpVersion -match '^25(\.|$)')) {
    throw "JDK 25 jpackage is required, but detected version '$jpVersion' from '$jpackageCmd'."
}
Write-Host "Using jpackage $jpVersion ($jpackageCmd)" -ForegroundColor Green

# Step 1: Maven clean package with explicit windows-x64 JavaFX natives
Write-Host '[1/3] Building Maven reactor and staging Windows x64 OpenJFX 25.0.5.1 runtime JARs...' -ForegroundColor Cyan
$mvnArgs = @('clean', 'package', '-Pwindows-x64')
if ($SkipTests) {
    $mvnArgs += '-DskipTests'
}
& mvn @mvnArgs
if ($LASTEXITCODE -ne 0) {
    throw "Maven build failed with exit code $LASTEXITCODE."
}

$InputDir = Join-Path $RepoRoot 'client\target\jpackage-input'
$MainJar = 'client-2.0.0.jar'
$IconPath = Join-Path $RepoRoot 'packaging\icons\aurelia-icon.ico'
$DistDir = Join-Path $RepoRoot 'dist'

if (-not (Test-Path (Join-Path $InputDir $MainJar))) {
    throw "Expected staged main JAR was not found at $(Join-Path $InputDir $MainJar)."
}
if (-not (Test-Path $IconPath)) {
    throw "Application icon was not found at $IconPath."
}

if (Test-Path $DistDir) {
    Remove-Item -LiteralPath $DistDir -Recurse -Force
}
New-Item -ItemType Directory -Path $DistDir | Out-Null

$CommonJpackageArgs = @(
    '--name', 'AureliaAuction',
    '--app-version', '2.0.0',
    '--vendor', 'Aurelia Auction House',
    '--description', 'Online Auction System — Authoritative Realtime Desktop Auction Platform',
    '--input', $InputDir,
    '--main-jar', $MainJar,
    '--main-class', 'com.auction.client.app.AuctionClientLauncher',
    '--icon', $IconPath,
    '--java-options', '--enable-native-access=ALL-UNNAMED',
    '--java-options', '-Dfile.encoding=UTF-8',
    '--dest', $DistDir
)

# Step 2: Build self-contained portable Windows x64 app-image
Write-Host '[2/3] Creating self-contained Windows x64 application image (dist\AureliaAuction)...' -ForegroundColor Cyan
$AppImageArgs = @('--type', 'app-image') + $CommonJpackageArgs
& $jpackageCmd @AppImageArgs
if ($LASTEXITCODE -ne 0) {
    throw "jpackage app-image creation failed with exit code $LASTEXITCODE."
}

Copy-Item -LiteralPath (Join-Path $RepoRoot 'auction.properties.example') `
          -Destination (Join-Path $DistDir 'AureliaAuction\auction.properties.example') -Force

Write-Host "Portable Windows app-image ready: $(Join-Path $DistDir 'AureliaAuction\AureliaAuction.exe')" -ForegroundColor Green

# Step 3: Optional Windows .exe installer (requires WiX Toolset v3 or v4+)
if ($BuildInstaller) {
    Write-Host '[3/3] Creating Windows .exe installer with Start Menu & Desktop shortcuts...' -ForegroundColor Cyan
    $hasWix = (Get-Command candle.exe -ErrorAction SilentlyContinue) -or (Get-Command wix.exe -ErrorAction SilentlyContinue)
    if (-not $hasWix) {
        Write-Warning 'WiX Toolset (wix.exe or candle.exe/light.exe) was not detected on PATH. Install WiX Toolset 3.14+ or 4/5 to build the .exe installer. The self-contained app-image in dist\AureliaAuction is complete and ready to run.'
        exit 0
    }

    $ExeArgs = @(
        '--type', 'exe',
        '--win-shortcut',
        '--win-menu',
        '--win-menu-group', 'Aurelia Auction House',
        '--win-dir-chooser',
        '--win-per-user-install'
    ) + $CommonJpackageArgs

    & $jpackageCmd @ExeArgs
    if ($LASTEXITCODE -ne 0) {
        throw "jpackage .exe installer creation failed with exit code $LASTEXITCODE."
    }
    Write-Host "Windows .exe installer created in: $DistDir" -ForegroundColor Green
} else {
    Write-Host '[3/3] Skipping .exe installer (pass -BuildInstaller when WiX Toolset is installed).' -ForegroundColor DarkGray
}
